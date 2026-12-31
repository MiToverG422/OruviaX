package com.mi.oruviax.launcher.pages

import android.graphics.*
import android.view.*
import android.widget.FrameLayout
import android.widget.RelativeLayout
import com.mi.oruviax.launcher.LAUNCHER_PACKAGE
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.BOOL
import com.mi.oruviax.launcher.layout.INT
import kotlin.math.roundToInt

/** Top-aligned native search and palette. Only touch layout params when the geometry changes. */
internal class LibraryLayout(private val panel: LibraryPanel) : ViewTreeObserver.OnPreDrawListener,
    ViewTreeObserver.OnGlobalLayoutListener {
    private val root = panel.apps
    private val host = panel.host
    private val ids = mutableMapOf<String, Int>()
    private val density = root.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun id(name: String) = ids.getOrPut(name) { root.resources.getIdentifier(name, "id", LAUNCHER_PACKAGE) }
    private fun view(name: String) = root.findViewById<View>(id(name))
    private fun dim(name: String) = root.resources.getIdentifier(name, "dimen", LAUNCHER_PACKAGE)
        .takeIf { it > 0 }?.let(root.resources::getDimensionPixelSize) ?: 0
    private val rowGap = dim("category_folder_padding_start")
    private val minHeight = dim("all_apps_search_content_height")
    val imeMargin = dim("all_apps_category_search_container_margin_bottom_search")
    private val search = checkNotNull(view("search_container_all_apps"))
    private val layer = view("apps_view_translate") as? ViewGroup
    val parents = listOfNotNull(layer, view("b_level_apps_view_translate"), view("all_apps_content"))
    private val barBounds = Rect()
    private val screenXY = IntArray(2)
    private var updating = false
    private var dirty = true
    private var insets: WindowInsets? = null
    private var shade: View? = null
    private var shadowHeight = -1
    private var shadowStart = -1
    private val blur = host.type("com.oplus.view.OplusViewBackgroundRenderEffect")
        ?.method("setBackgroundRenderEffect", RenderEffect::class.java, View::class.java)
    var status = 0
        private set
    var content = 0
        private set

    fun attach() {
        if (layer != null && blur != null) {
            val backdrop = View(root.context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setBackgroundColor(Color.TRANSPARENT)
            }
            val top = (search.parent as? View)?.takeIf { it.parent === layer } ?: search
            layer.addView(backdrop, layer.indexOfChild(top), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
            shade = backdrop
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(this)
        root.viewTreeObserver.addOnPreDrawListener(this)
        root.requestLayout()
    }

    fun detach() {
        root.viewTreeObserver.takeIf { it.isAlive }?.apply {
            removeOnGlobalLayoutListener(this@LibraryLayout)
            removeOnPreDrawListener(this@LibraryLayout)
        }
    }

    override fun onGlobalLayout() { dirty = true }
    override fun onPreDraw(): Boolean {
        if (panel.active) host.bind("library insets") {
            pin(false)
            if (dirty || insets != root.rootWindowInsets) refresh()
        }
        return true
    }

    fun pin(horizontal: Boolean) {
        for (parent in parents) {
            if (parent.translationY != 0f) parent.translationY = 0f
            if (parent.scaleX != 1f) parent.scaleX = 1f
            if (parent.scaleY != 1f) parent.scaleY = 1f
            if (horizontal) { parent.alpha = 1f; parent.visibility = View.VISIBLE }
        }
        if (search.translationY != 0f) search.translationY = 0f
    }

    fun top(view: View): Int {
        var current = view
        var result = 0
        while (current !== root) {
            result += current.top
            current = current.parent as? View ?: break
        }
        return result.coerceAtLeast(0)
    }

    private fun View.pad(top: Int = 0, bottom: Int = 0) {
        if (paddingTop != top || paddingBottom != bottom) setPadding(paddingLeft, top, paddingRight, bottom)
    }

    private fun list(node: View?, bottom: Int, start: Int = content) {
        if (node !is ViewGroup) return
        node.pad((start - top(node)).coerceAtLeast(0), bottom)
        node.clipChildren = true
        node.clipToPadding = false
    }

    fun refresh() {
        if (updating || !panel.active) return
        updating = true
        try { arrange() } finally { updating = false }
    }

    private fun arrange() {
        insets = root.rootWindowInsets
        dirty = false
        root.pad()
        root.clipChildren = true
        for (parent in parents) {
            parent.pad()
            val p = parent.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (p.topMargin != 0 || p.bottomMargin != 0) {
                p.topMargin = 0
                p.bottomMargin = 0
                parent.layoutParams = p
            }
        }
        pin(false)
        view("all_apps_bg_layer")?.takeIf { it.background != null }?.background = null
        for (name in arrayOf("drawer_tab_view", "category_tab_header", "category_tab", "all_apps_menu", "all_apps_header")) {
            view(name)?.visibility = View.GONE
        }
        val bars = insets?.getInsets(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout())?.top
            ?: (root.member("mInsets") as? Rect)?.top ?: 0
        val bottom = insets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
        val keyboard = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        root.getLocationInWindow(screenXY)
        status = (bars - screenXY[1]).coerceAtLeast(0)
        val row = status + dp(8)
        val height = maxOf(minHeight, view("drawer_search_container_bg")?.measuredHeight ?: 0,
            view("color_filter_container_view")?.measuredHeight ?: 0).takeIf { it > 0 } ?: dp(48)
        content = row + height + dp(4)
        val width = (root.width.takeIf { it > 0 } ?: panel.drawer.width) - rowGap
        val params = search.layoutParams as? RelativeLayout.LayoutParams ?: return
        val margin = (row - top(search.parent as View)).coerceAtLeast(0)
        val resize = width > 0 && width != params.width
        if (resize || params.topMargin != margin || params.bottomMargin != 0 ||
            params.getRule(RelativeLayout.ALIGN_PARENT_TOP) == 0 || params.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) != 0) {
            params.apply {
                if (resize) this.width = width
                removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
                removeRule(RelativeLayout.ALIGN_PARENT_START)
                removeRule(RelativeLayout.ALIGN_PARENT_END)
                removeRule(RelativeLayout.ALIGN_PARENT_LEFT)
                removeRule(RelativeLayout.ALIGN_PARENT_RIGHT)
                addRule(RelativeLayout.CENTER_HORIZONTAL)
                addRule(RelativeLayout.ALIGN_PARENT_TOP)
                marginStart = 0
                marginEnd = 0
                setMargins(0, margin, 0, 0)
            }
            search.layoutParams = params
            if (resize) host.bind("palette width") { search.javaClass.method("resetColorFilter", BOOL)?.invoke(search, false) }
        }
        search.pad(search.paddingTop)
        shade?.let { background ->
            if (shadowHeight != content || shadowStart != status) {
                shadowHeight = content
                shadowStart = status
                background.layoutParams = background.layoutParams.apply { this.height = content }
                host.bind("library gradient") {
                    val mask = LinearGradient(0f, status.toFloat(), 0f, content.toFloat(),
                        Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                    val radius = 24f * density
                    val effect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    blur?.invoke(null, RenderEffect.createBlendModeEffect(effect, RenderEffect.createShaderEffect(mask),
                        BlendMode.DST_IN), background)
                }
            }
        }
        for (name in arrayOf("all_apps_tabs_view_pager", "all_apps_search", "all_apps_color_filter_paged_view")) {
            val box = view(name) as? ViewGroup ?: continue
            box.pad()
            val p = box.layoutParams as? RelativeLayout.LayoutParams ?: continue
            val inset = if (name == "all_apps_search") keyboard else 0
            if (p.getRule(RelativeLayout.BELOW) != 0 || p.topMargin != 0 || p.bottomMargin != inset) {
                p.removeRule(RelativeLayout.BELOW)
                p.topMargin = 0
                p.bottomMargin = inset
                box.layoutParams = p
            }
        }
        val nav = bottom + dp(8)
        list(panel.category, nav)
        list(root.query("getMainRecyclerView") as? View, nav)
        val safe = (bottom - keyboard).coerceAtLeast(0) + dp(8)
        list(view("apps_list_view_search"), safe)
        list(view("apps_list_view_search_animate"), safe)
        val palette = view("all_apps_color_filter_paged_view") as? ViewGroup ?: return
        for (index in 0 until palette.childCount) {
            val page = palette.getChildAt(index) as? ViewGroup ?: continue
            val title = page.findViewById<View>(id("title_color_filter")) ?: continue
            val grid = page.findViewById<ViewGroup>(id("apps_list_view_color_filter")) ?: continue
            val titleParams = title.layoutParams as? FrameLayout.LayoutParams ?: continue
            val y = (content + dp(8) - top(page)).coerceAtLeast(0)
            val gravity = Gravity.TOP or Gravity.START
            if (titleParams.gravity != gravity || titleParams.topMargin != y || titleParams.bottomMargin != 0) {
                titleParams.gravity = gravity
                titleParams.topMargin = y
                titleParams.bottomMargin = 0
                title.layoutParams = titleParams
            }
            val gridParams = grid.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (gridParams.height != -1 || gridParams.gravity != Gravity.TOP ||
                gridParams.topMargin != 0 || gridParams.bottomMargin != 0) {
                gridParams.height = ViewGroup.LayoutParams.MATCH_PARENT
                gridParams.gravity = Gravity.TOP
                gridParams.topMargin = 0
                gridParams.bottomMargin = 0
                grid.layoutParams = gridParams
            }
            list(grid, nav, content + dp(20) + (titleParams.height.takeIf { it > 0 } ?: title.measuredHeight))
            val pivot = row + height / 2f - top(page)
            page.pivotY = pivot
            palette.javaClass.field("serachContainerCenterHeight", "searchContainerCenterHeight")
                ?.setFloat(palette, page.height - pivot)
        }
    }

    fun syncSearch(rect: Rect) {
        if (rect.isEmpty || rect == barBounds) return
        val bg = view("drawer_search_container_bg") ?: return
        val method = root.javaClass.method("setSearchbgBounds", View::class.java, INT, INT, INT, INT)
        if (method != null) method.invoke(root, bg, rect.left, rect.top, rect.right, rect.bottom)
        else root.javaClass.method("setSearchbgBounds", INT, INT, INT, INT, View::class.java)
            ?.invoke(root, rect.left, rect.top, rect.right, rect.bottom, bg)
        barBounds.set(rect)
        bg.invalidateOutline()
    }

    fun prepareReturn(folder: ViewGroup?) {
        refresh()
        for (v in listOfNotNull(root, folder)) {
            if (!v.isAttachedToWindow || v.isInLayout || !v.isLayoutRequested || v.width <= 0 || v.height <= 0) continue
            v.measure(View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
            v.layout(v.left, v.top, v.right, v.bottom)
        }
    }

    fun restoreFolder() {
        val controller = root.member("mBackgroundAnimationManager")
        controller.query("resetFolderAnimState")
        controller.query("cancelFolderCloseSearchRelatedAnimAndResetToClosedState")
        controller?.javaClass?.field("mBlur")?.setFloat(controller, 0f)
        layer?.setRenderEffect(null)
        parents.forEach { it.alpha = 1f }
        panel.category?.let { grid ->
            for (i in 0 until grid.childCount) grid.getChildAt(i).apply { alpha = 1f; scaleX = 1f; scaleY = 1f }
        }
        dirty = true
    }
}
