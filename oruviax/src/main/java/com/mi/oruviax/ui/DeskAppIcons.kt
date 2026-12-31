package com.mi.oruviax.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Process
import android.provider.Settings
import android.util.DisplayMetrics
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.withTranslation
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One launch component and one UX configuration. The caller caches the rendered sizes off the UI thread. */
internal class DeskAppIcons(
    context: Context,
    private val packageName: String,
    activityName: String?,
    private val config: Long?,
    private val dark: Boolean,
    private val native: Boolean = true,
    private val defaultIcon: Boolean = false,
    private val manualShape: Boolean = false,
) {
    private val app = context.applicationContext
    private val requested = activityName?.takeIf { it.isNotBlank() }?.let {
        ComponentName.createRelative(packageName, it)
    }
    private val ux = config?.takeIf { it > 0L } ?: 0x20L
    private val theme = (ux ushr 4).toInt() and 15
    private val systemCorner = deskSystemCorner(config)
    private val alwaysNight = ux and (1L shl 10) != 0L
    private val darkIcons = ux and (1L shl 61) != 0L
    private val assets by lazy { DeskAppIconFiles(packageName, component?.className) }
    private val launcher by lazy {
        runCatching { app.packageManager.getResourcesForApplication("com.android.launcher") }.getOrNull()
    }
    private val prefixes by lazy {
        val id = app.resources.uxResourceId("oplus_uxicon_common_style_prefix", "array", "oplus")
        if (id == 0) emptyArray() else app.resources.getStringArray(id)
    }
    private val entry by lazy {
        runCatching {
            val entries = app.getSystemService(LauncherApps::class.java)
                ?.getActivityList(packageName, Process.myUserHandle())
            entries?.firstOrNull { requested == null || it.componentName == requested }
        }.getOrNull()
    }
    private val component by lazy { requested ?: entry?.componentName }
    private val launcherIcon by lazy {
        runCatching { entry?.getIcon(DisplayMetrics.DENSITY_DEVICE_STABLE) }.getOrNull()
    }
    private val activityIcon by lazy {
        val pm = app.packageManager
        component?.let { runCatching { pm.getActivityIcon(it) }.getOrNull() }
            ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
            ?: launcherIcon
    }
    private val coverIcon by lazy { activityIcon?.let { deskCoverIcon(it, app.resources) } }
    private val coverColor by lazy { coverIcon?.let { deskCoverColor(it) } ?: Color.BLACK }
    private val monoColors by lazy { monoColors() }
    private val placeholder by lazy {
        if (defaultIcon) app.packageManager.defaultActivityIcon
        else app.packageManager.getApplicationIcon("android")
    }

    @Volatile
    internal var lastSource: String? = null
        private set

    @Synchronized
    fun load(
        w: Int, h: Int, widthPx: Int, heightPx: Int, radiusPx: Float, corner: Int,
        masks: MutableMap<Bitmap, DeskBitmapMask>? = null,
    ): Bitmap? {
        lastSource = null
        if (w !in 1..2 || h !in 1..2 || widthPx <= 0 || heightPx <= 0 || !validName.matches(packageName)) return null
        // The OEM path loses its smooth corners on a software bitmap canvas.
        // Preserve the uncropped pixels for the RenderNode that draws the frame.
        val defer = native && corner == 0 && masks != null
        fun mask() = deskAppMask(widthPx, heightPx, radiusPx, corner, native)
        fun uncut(image: Bitmap): Bitmap {
            checkNotNull(masks)[image] = DeskBitmapMask(image, mask())
            return image
        }
        if (defaultIcon || packageName == "android") {
            // The ONextBox grid overrides FeatureIcon's list defaults with
            // a 34 dp glyph on a 54 dp plate. Missing apps fill the plate.
            lastSource = if (defaultIcon) "default" else "framework"
            val side = minOf(widthPx, heightPx)
            val px = if (defaultIcon) side else (side * 34f / 54f).roundToInt().coerceAtLeast(1)
            val glyph = if (defaultIcon && (manualShape || corner != systemCorner)) {
                placeholder.renderDeskPlate(px, px, systemCorner, corner)
            } else placeholder.renderDeskAppIcon(px, px)
            val color = if (defaultIcon) deskCoverColor(glyph) else Color.WHITE
            return bitmap(widthPx, heightPx).also {
                val canvas = Canvas(it)
                if (defer) uncut(it) else canvas.clipPath(mask())
                canvas.drawColor(color)
                canvas.drawBitmap(glyph, null, centered(widthPx, heightPx, px, px), null)
            }
        }
        val art = if (w == 1 && h == 1) {
            val icon = launcherIcon ?: activityIcon ?: return null
            lastSource = if (launcherIcon != null) "launcher" else "package"
            // Keep designer masks in follow mode. A manual shape owns the entire mask,
            // even when a theme with no corresponding slider stop decodes as stop 0.
            if (!manualShape && corner == systemCorner) return icon.renderDeskAppIcon(widthPx, heightPx)
            icon.renderDeskPlate(widthPx, heightPx, systemCorner, corner) {
                // LauncherApps may flatten the icon although the same activity still
                // exposes the original adaptive layers through PackageManager.
                (activityIcon as? AdaptiveIconDrawable)?.takeUnless { it === icon }
            }
        } else {
            val suffix = "_${w}x$h"
            val pair = runCatching { morph(suffix, widthPx, heightPx) }.getOrNull()
            pair ?: run {
                val icon = coverIcon ?: return null
                lastSource = "coverup"
                val color = when {
                    theme == 3 -> monoColors.first
                    theme == 7 -> 0xff0f0f0f.toInt()
                    theme == 2 && darkIcons && (dark || alwaysNight) -> 0xff151515.toInt()
                    else -> 0xb2000000.toInt() or (coverColor and 0xffffff)
                }
                deskAppCover(launcher, icon, suffix, widthPx, heightPx, color, theme !in 4..5)
            }
        }
        if (defer && art.width == widthPx && art.height == heightPx) return uncut(art)
        // UxMorphAdaptiveIconDrawable lays out the layers at source resolution and crops once.
        val scale = maxOf(widthPx.toFloat() / art.width, heightPx.toFloat() / art.height)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate((widthPx - art.width * scale) * .5f, (heightPx - art.height * scale) * .5f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
        }
        return bitmap(widthPx, heightPx).also {
            if (defer) {
                Canvas(it).drawRect(0f, 0f, widthPx.toFloat(), heightPx.toFloat(), paint)
                uncut(it)
            } else Canvas(it).drawPath(mask(), paint)
        }
    }

    private fun morph(suffix: String, width: Int, height: Int): Bitmap? {
        if (theme == 3) {
            val side = minOf(width, height)
            val source = assets.read("monochrome$suffix") ?: assets.read("monochrome")
                ?: (activityIcon as? AdaptiveIconDrawable)?.monochrome?.renderDeskAppIcon(side, side)
                ?: return null
            val (background, foreground) = monoColors
            val target = if (width != height && kotlin.math.abs(source.width.toFloat() / source.height - 1) < .1f) {
                Rect((width - side) / 2, (height - side) / 2, (width + side) / 2, (height + side) / 2)
            } else {
                val scale = maxOf(width.toFloat() / source.width, height.toFloat() / source.height)
                centered(width, height, (source.width * scale).roundToInt(), (source.height * scale).roundToInt())
            }
            lastSource = "monochrome"
            return bitmap(width, height).also {
                val canvas = Canvas(it)
                canvas.drawColor(background)
                canvas.drawBitmap(source, null, target, Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = BlendModeColorFilter(foreground, BlendMode.SRC_IN)
                })
            }
        }
        if (theme == 7 || theme == 2 && darkIcons && (alwaysNight || dark)) {
            assets.read("rec_night$suffix")?.let { fg ->
                val colors = if (theme == 7) intArrayOf(0xff0f0f0f.toInt())
                    else intArrayOf(0xff383838.toInt(), 0xff151515.toInt())
                val bg = bitmap(fg.width, fg.height)
                val canvas = Canvas(bg)
                if (colors.size == 1) canvas.drawColor(colors.first()) else {
                    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
                        setBounds(0, 0, fg.width, fg.height)
                        draw(canvas)
                    }
                }
                canvas.drawBitmap(fg, 0f, 0f, null)
                lastSource = "rec_night$suffix"
                return bg
            }
            // Both night modes require their own foreground. Missing night
            // art goes directly to the cover, never to a daylight pair.
            return null
        }
        val single = when (theme) {
            1 -> prefixes.getOrNull(2) ?: "mat"
            4 -> prefixes.getOrNull(3) ?: "peb"
            6 -> prefixes.getOrNull(4) ?: "day"
            2 -> null
            else -> return null
        }
        if (!single.isNullOrEmpty()) {
            assets.read(single + suffix)?.let {
                lastSource = single + suffix
                return it
            }
        }
        val fgName = (prefixes.getOrNull(0) ?: "recfg") + suffix
        val fg = assets.read(fgName) ?: return null
        val bg = assets.read((prefixes.getOrNull(1) ?: "recbg") + suffix) ?: return null
        val scale = if (fg.width <= bg.width && fg.height <= bg.height) 1f else {
            val x = if (suffix == "_1x2") 1f else .75f
            val y = if (suffix == "_2x1") 1f else .75f
            minOf(bg.width * x / fg.width, bg.height * y / fg.height)
        }
        val box = centered(bg.width, bg.height, (fg.width * scale).roundToInt(), (fg.height * scale).roundToInt())
        Canvas(bg).drawBitmap(fg, null, box, Paint(Paint.FILTER_BITMAP_FLAG))
        lastSource = fgName
        return bg
    }

    private fun monoColors(): Pair<Int, Int> {
        val night = alwaysNight || dark && darkIcons
        if (ux and (1L shl 60) != 0L) {
            val palette = runCatching {
                Settings.System.getString(app.contentResolver, "icon_material_style_and_seed_color")
                    ?.split(',')?.takeIf { it.size >= 6 }?.let {
                        val i = if (night) 4 else 2
                        it[i + 1].toInt() to it[i].toInt()
                    }
            }.getOrNull()
            if (palette != null) return palette
            val bg = launcher?.iconColor("couiIconColorMasterBackground")
            val fg = launcher?.iconColor("couiIconColorMasterForeground")
            if (bg != null && fg != null) return bg to fg
        }
        val accent = app.getColor(android.R.color.system_accent1_100)
        return if (night) app.getColor(android.R.color.system_neutral1_800) to accent
            else accent to app.getColor(android.R.color.system_neutral2_700)
    }
}

// These resources belong to the installed launcher or OEM framework. They
// have no entry in our R class and their integer IDs vary across firmware.
@android.annotation.SuppressLint("DiscouragedApi")
internal fun Resources.uxResourceId(name: String, type: String, owner: String = "com.android.launcher") =
    getIdentifier(name, type, owner)

private fun Resources.iconColor(name: String): Int? =
    uxResourceId(name, "color").takeIf { it != 0 }?.let { getColor(it, null) }

private val validName = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*")

/** C17 BuildInThemeIconLoaderFactory. Only the user-visible UX icon directories are consulted. */
private class DeskAppIconFiles(pkg: String, activity: String?) {
    private val dirs: List<File>
    private val prefix: String?

    init {
        val root = listOf("my_product", "my_stock", "my_region", "my_carrier")
            .map { File("/$it/media/theme/uxicons") }.firstOrNull { it.isDirectory }
        val density = when {
            root != null && File(root, "hdpi").isDirectory -> "hdpi"
            DisplayMetrics.DENSITY_DEVICE_STABLE > 480 -> "xxxhdpi"
            DisplayMetrics.DENSITY_DEVICE_STABLE > 320 -> "xxhdpi"
            else -> "xhdpi"
        }
        val names = if (density == "hdpi") listOf(density) else listOf(density, "xxxhdpi", "xxhdpi", "xhdpi").distinct()
        dirs = buildList {
            add(File("/data/oplus/uxicons", pkg))
            if (root != null) for (name in names) add(File(root, "$name/$pkg"))
        }
        prefix = when {
            activity.isNullOrBlank() || '/' in activity || '\\' in activity -> null
            pkg == "com.android.contacts" && activity == "com.android.contacts.DialtactsActivityAlias" -> "dialer_"
            pkg == "com.android.contacts" || dirs.take(2).any { File(it, "ux_component.png").isFile } -> "${activity}_"
            else -> null
        }
    }

    fun read(name: String): Bitmap? {
        if ('/' in name || '\\' in name) return null
        for (stem in listOfNotNull(prefix?.plus(name), name)) {
            for (dir in dirs) {
                val file = File(dir, "$stem.png")
                if (!file.isFile || !file.canRead()) continue
                val icon = runCatching {
                    file.inputStream().use { stream ->
                        BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inMutable = true })
                    }
                }.getOrNull()
                if (icon != null) return icon
            }
        }
        return null
    }
}

private fun bitmap(width: Int, height: Int) = createBitmap(width, height)

private fun centered(w: Int, h: Int, width: Int, height: Int) = Rect(
    (w - width) / 2, (h - height) / 2, (w - width) / 2 + width, (h - height) / 2 + height,
)

internal fun Drawable.renderDeskAppIcon(width: Int, height: Int, unmask: Boolean = false): Bitmap {
    val saved = Rect(bounds)
    val image = bitmap(width, height)
    try {
        setBounds(0, 0, width, height)
        val canvas = Canvas(image)
        if (unmask) drawDeskLayers(canvas) else draw(canvas)
    } finally {
        bounds = saved
    }
    return image
}

private fun Drawable.drawDeskLayers(canvas: Canvas) {
    if (this !is AdaptiveIconDrawable || background == null && foreground == null) {
        draw(canvas)
        return
    }
    // C17 can wrap a single layer or another adaptive icon as the background.
    // Keep each child's original size and centered inset. Its public bounds do
    // not include the separate position tracked by AdaptiveIconDrawableExtImpl.
    fun drawLayer(layer: Drawable, unwrap: Boolean) {
        val rect = layer.bounds
        canvas.withTranslation(bounds.exactCenterX() - rect.exactCenterX(),
            bounds.exactCenterY() - rect.exactCenterY()) {
            if (unwrap) layer.drawDeskLayers(this) else layer.draw(this)
        }
    }
    background?.let { drawLayer(it, unwrap = true) }
    foreground?.let { drawLayer(it, unwrap = background == null) }
}

internal fun Drawable.renderDeskPlate(
    width: Int, height: Int, systemCorner: Int, corner: Int,
    alternative: (() -> AdaptiveIconDrawable?)? = null,
): Bitmap {
    val art = renderDeskAppIcon(width, height, unmask = true)
    // PackageManager can also return a flattened launcher bitmap with no layers.
    // A second clip alone cannot restore the corners discarded by the circular mask.
    if (systemCorner == 2 && corner != 2 && width == height && art[0, 0] ushr 24 == 0) {
        val pixels = IntArray(width * height)
        art.getPixels(pixels, 0, width, 0, 0, width, height)
        if (hasDeskCircleMask(pixels, width)) {
            val layers = runCatching { alternative?.invoke()?.renderDeskAppIcon(width, height, unmask = true) }.getOrNull()
            if (layers != null && layers[0, 0] ushr 24 == 255 &&
                layers[width - 1, height - 1] ushr 24 == 255) return layers
            extendDeskCircleEdges(pixels, width)
            art.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
    return art
}

/** Repair only a full-size circular plate. Leave letter marks, transparent
 * artwork, inset badges and silhouettes with interior holes untouched. */
internal fun hasDeskCircleMask(pixels: IntArray, side: Int): Boolean {
    if (side < 24 || pixels.size != side * side) return false
    val radius = side * .5f
    val centre = radius - .5f
    val inner = (radius - 1.5f) * (radius - 1.5f)
    val outer = (radius + 1.5f) * (radius + 1.5f)
    for (y in 0 until side) {
        val dy = y - centre
        for (x in 0 until side) {
            val dx = x - centre
            val distance = dx * dx + dy * dy
            val alpha = pixels[y * side + x] ushr 24
            if (distance < inner && alpha != 255 || distance > outer && alpha != 0) return false
        }
    }
    return true
}

// Only called for a verified full-size circular mask.
internal fun extendDeskCircleEdges(pixels: IntArray, side: Int) {
    val radius = side * .5f
    val centre = radius - .5f
    // Extend the local colour along the radius, without rescaling the artwork
    // or tinting the entire plate with a single dominant colour.
    for (y in 0 until side) {
        val dy = y - centre
        for (x in 0 until side) {
            val index = y * side + x
            if (pixels[index] ushr 24 == 255) continue
            val dx = x - centre
            val scale = (radius - 2.5f) / sqrt(dx * dx + dy * dy)
            val sx = (centre + dx * scale).roundToInt()
            val sy = (centre + dy * scale).roundToInt()
            pixels[index] = pixels[sy * side + sx]
        }
    }
}
