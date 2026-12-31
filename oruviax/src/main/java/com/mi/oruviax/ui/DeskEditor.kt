package com.mi.oruviax.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt

/** Grid coordinates are logical columns, while all touch and drag rectangles are in root pixels. */
internal class DeskMetrics(
    val columns: Int, val cell: Size, val side: Float, val top: Float, val rtl: Boolean,
    val w2: Float = cell.width + side,
    val labelReach: Float = 0f,
) {
    var grid: LayoutCoordinates? = null
    // Drag, hover and landing all use the resting grid even while a folder
    // scales its parent. Keep the actual scroll offset inside the workspace.
    var workspace: LayoutCoordinates? = null
    val origin: Offset get() {
        val child = grid?.takeIf { it.isAttached } ?: return Offset.Zero
        val plane = workspace?.takeIf { it.isAttached } ?: return child.localToRoot(Offset.Zero)
        val local = plane.localPositionOf(child, Offset.Zero)
        val centre = Offset(plane.size.width * .5f, plane.size.height * .5f)
        return plane.localToRoot(centre) - centre + local
    }
    fun left(item: DeskItem) = cell.width * if (rtl) columns - item.x - item.w else item.x
    fun plate(item: DeskItem) = localPlate(item).translate(origin)
    fun localPlate(item: DeskItem): Rect {
        val width = if (item.w == 2) w2 else side
        return Rect(Offset(left(item) + (cell.width * item.w - width) / 2f, item.y * cell.height + top),
            Size(width, side + (item.h - 1) * cell.height))
    }
    fun accepts(other: DeskItem, pos: Offset, gridOrigin: Offset = origin): Boolean {
        val plate = localPlate(other).translate(gridOrigin)
        if (other.w == 1 && other.h == 1) return (pos - plate.center).getDistance() <= side * .45f
        val tolerance = if (other.folder) 2f else side * .01f
        return (pos - plate.intersectPoint(pos)).getDistanceSquared() <= tolerance * tolerance
    }

    fun direction(
        item: DeskItem, center: Offset, layout: DeskLayout, moving: Set<String>, gridOrigin: Offset = origin,
    ): DeskDirection {
        var left = item.x
        var right = item.x + item.w
        var first = item.y
        var last = item.y + item.h
        for (other in layout.items) {
            if (other.id in moving || other.x >= item.x + item.w || other.x + other.w <= item.x ||
                other.y >= item.y + item.h || other.y + other.h <= item.y) continue
            left = minOf(left, other.x)
            right = maxOf(right, other.x + other.w)
            first = minOf(first, other.y)
            last = maxOf(last, other.y + other.h)
        }
        val local = center - gridOrigin
        val x = if (rtl) columns * cell.width - local.x else local.x
        val dx = if (right - left == columns) 0f else ((left + right) * .5f * cell.width - x) / item.w
        val dy = ((first + last - 1) * .5f * cell.height + top + side * .5f - local.y) / item.h
        return DeskDirection.from(dx, dy)
    }
    fun cellBounds(item: DeskItem) = cellBounds(item, origin)
    private fun cellBounds(item: DeskItem, at: Offset) = Rect(at + Offset(left(item), item.y * cell.height),
        Size(cell.width * item.w, cell.height * item.h))

    // A navigation anchor is local to its cell, independent of workspace scroll.
    fun touchRegion(item: DeskItem) = touchBounds(item, Offset.Zero).translate(-cellBounds(item, Offset.Zero).topLeft)

    fun touchBounds(item: DeskItem, at: Offset = origin): Rect {
        val icon = localPlate(item).translate(at)
        val dx = icon.width * .1f
        val dy = icon.height * .1f
        return Rect(icon.left - dx, icon.top - dy, icon.right + dx, icon.bottom + dy + labelReach)
            .intersect(cellBounds(item, at))
    }

    fun hit(p: Offset, layout: DeskLayout, badgeSizePx: Float = 0f): DeskItem? {
        val at = origin
        return layout.items.firstOrNull { item ->
            if (!cellBounds(item, at).contains(p)) return@firstOrNull false
            if (touchBounds(item, at).contains(p)) return@firstOrNull true
            if (badgeSizePx <= 0f) return@firstOrNull false
            val icon = localPlate(item).translate(at)
            val outset = badgeSizePx * (5f / 19f)
            val x = if (rtl) icon.left - outset else icon.right + outset - badgeSizePx
            Rect(Offset(x, icon.top - outset), Size(badgeSizePx, badgeSizePx)).contains(p)
        }
    }
}

internal class DeskResize(val item: DeskItem, val start: Offset) {
    var delta by mutableStateOf(Offset.Zero)
    var span = item.w to item.h
    var anchor = item
    var region = item
    var origin = Offset.Zero
    var filtered: Offset? = null
    var switching = false
    var releaseVelocity = Offset.Zero
    var released = false
}

internal class DeskDrag(
    val items: List<DeskItem>,
    val sources: List<Rect>,
    val down: Offset,
    val fromFolder: String?,
) {
    val ids = items.map { it.id }
    val moving = ids.toSet()
    val receivers = mutableMapOf<String, DeskReceiver>()
    val head get() = items.first()
    var initialScale = 1f
    var initialLift = 0f
    var pointer by mutableStateOf(down)
    val center get() = sources.first().center + pointer - down
    var hover by mutableStateOf<String?>(null)
    var sourcePlateAlpha by mutableFloatStateOf(1f)
    var inside by mutableStateOf<String?>(null)
    var destination by mutableStateOf<List<Rect>?>(null)
    var labelsReady by mutableStateOf(false)
    var reveal by mutableFloatStateOf(0f)
    var releaseVelocity = Offset.Zero
    private val motion = if (items.size > 1) DeskMotionSamples() else null
    fun sampleMotion(time: Long) = motion?.add(pointer, time)
    fun resetMotion() = motion?.reset()
    fun dropVelocity() = motion?.velocity(releaseVelocity) ?: releaseVelocity
    var returning = false
    var edgeScrolled = false
    var placement: Pair<Int, Int>? = null
    var placementOutline: DeskItem? = null
    var dropHint by mutableStateOf<DeskItem?>(null)
    val reorder = DeskReorderAlarm()
    var enterTime = 0L
    var leavingSince: Long? = null
    var openSpot: Offset? = null
    var lastSortPoint: Offset? = null
    var sortTime = 0L
    var folderResponses: Map<String, Float> = emptyMap()

    // MOVE and the display clock often ask about the same point. Reuse only the
    // spatial result, including misses. Hover, alarm and release still run on every tick.
    private var hitLayout: DeskLayout? = null
    private var hitGrid: DeskMetrics? = null
    private var hitOrigin = Offset.Zero
    private var hitCenter = Offset.Zero
    private var hitItem: DeskItem? = null

    fun targetAt(grid: DeskMetrics, layout: DeskLayout, origin: Offset, point: Offset): DeskItem? {
        if (head.folder) return null
        if (hitLayout === layout && hitGrid === grid && hitOrigin == origin && hitCenter == point) return hitItem
        hitLayout = layout
        hitGrid = grid
        hitOrigin = origin
        hitCenter = point
        hitItem = layout.items.firstOrNull { other ->
            other.id !in moving && (!other.folder || other.members.none { it in moving }) &&
                grid.accepts(other, point, origin)
        }
        return hitItem
    }
}

/** Only commit() writes storage. Candidate moves always start from the same untouched arrangement. */
internal class DeskEditor(
    val ids: List<String>, private val storage: DeskStorage?, savedFolder: MutableState<String?>,
    initialColumns: Int = 4,
) {
    // Register saved anchors on the first frame of a return or activity restore.
    var layout by mutableStateOf(storage?.load(initialColumns, ids) ?: DeskLayout.initial(initialColumns, ids))
        private set
    var metrics: DeskMetrics? = null
    var depth: DeskDepth? = null
    var workspace: LayoutCoordinates? = null
        set(value) {
            field = value
            metrics?.workspace = value
        }
    var root: LayoutCoordinates? = null
    var folderBounds = Rect.Zero
    var exitingFolder by mutableStateOf<DeskItem?>(null)
    var folderGrid: DeskFolderGrid? = null
    var toolbar: LayoutCoordinates? = null
    var gestureId = 0
        private set
    val children = mutableMapOf<String, LayoutCoordinates>()
    val previewChildren = mutableMapOf<String, LayoutCoordinates>()
    val previewPagers = mutableStateMapOf<String, PagerState>()
    var previewReturn by mutableStateOf<DeskPreviewReturn?>(null)
    val presses = mutableMapOf<String, LauncherPress>()
    var folder by savedFolder
    var openGeneration by mutableIntStateOf(0)
        private set
    val childTargets = mutableMapOf<String, LayoutCoordinates>()
    fun childTarget(id: String) = childTargets[id]?.takeIf { it.isAttached }?.boundsInRoot() ?: childRect(id)
    var viewportTop by mutableFloatStateOf(0f)
    var viewportBottom by mutableFloatStateOf(0f)
    // A claimed hold can still turn into a drag before the shortcut window opens.
    var preDrag by mutableStateOf<String?>(null)
        private set
    var focus by mutableStateOf<String?>(null)
    var multiple by mutableStateOf(false)
    var selected by mutableStateOf(emptyList<String>())
    var drag by mutableStateOf<DeskDrag?>(null)
    var resize by mutableStateOf<DeskResize?>(null)
    var preview by mutableStateOf<DeskLayout?>(null)
    // The committed layout is already final while LauncherDelegate finishes
    // destroying the source folder. Never use that visual copy for hit tests.
    var replacing by mutableStateOf<DeskLayout?>(null)
        private set
    fun finishReplacement(snapshot: DeskLayout) {
        if (replacing === snapshot) replacing = null
    }
    val editing get() = multiple || preDrag != null || focus != null || resize != null
    val candidate get() = preview ?: layout
    val editRows: Int get() {
        val grid = metrics
        // Include one viewport of blank cells. Using the scrolled grid origin
        // here would append another row every time the user reached the end.
        val visible = if (grid == null) 0 else
            kotlin.math.ceil((viewportBottom - viewportTop) / grid.cell.height).toInt()
        return maxOf(4, visible, (layout.items.maxOfOrNull { it.y + it.h } ?: 1) + 2)
    }
    fun item(id: String?) = if (id == null) null else layout.items.find { it.id == id }
    fun shortcut(id: String?): DeskItem? {
        if (id == null) return null
        val parent = activeFolder ?: return item(id)
        return if (id in parent.members) DeskItem(id, 0, 0) else null
    }
    val activeFolder get() = item(folder)?.takeIf { it.folder }
    val origin get() = root?.takeIf { it.isAttached }?.localToRoot(Offset.Zero) ?: Offset.Zero
    fun childRect(id: String) = children[id]?.takeIf { it.isAttached }?.boundsInRoot()?.takeUnless { it.isEmpty }
    private fun previewRect(id: String, parent: DeskItem, grid: DeskMetrics): Rect? {
        val target = previewChildren[id]?.takeIf { it.isAttached }?.boundsInRoot() ?: return null
        return target.takeIf { !it.isEmpty && grid.plate(parent).contains(it.center) }
    }
    fun attach(grid: DeskMetrics) {
        if (grid !== metrics) {
            if (metrics != null) cancel()
            metrics = grid
            grid.workspace = workspace
        }
        if (layout.columns != grid.columns) {
            layout = storage?.load(grid.columns, ids) ?: layout.fit(grid.columns, ids)
        }
        if (folder != null && activeFolder == null) folder = null
    }
    fun resetLayout() {
        done()
        folder = null
        exitingFolder = null
        previewReturn = null
        layout = DeskLayout.initial(metrics?.columns ?: layout.columns, ids)
        storage?.resetLayout()
    }

    fun commit(next: DeskLayout?) {
        if (next == null || next == layout) return
        replacing = null
        layout = next
        storage?.save(next)
        if (activeFolder == null) folder = null
        if (item(focus) == null) focus = null
    }
    fun cancel() {
        gestureId++
        preDrag = null
        replacing = null
        drag?.let { if (it.destination == null) folder = it.fromFolder }
        preview = null
        drag = null
        resize = null
    }
    // Back keeps the returning artwork alive. A detached grid instead calls cancel().
    fun cancelGesture() {
        val active = drag?.takeIf { it.destination == null } ?: return cancel()
        gestureId++
        finishDrag(active, accepted = false)
    }
    fun done() {
        cancel()
        focus = null
        multiple = false
        selected = emptyList()
    }
    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }
    fun multi() {
        val first = shortcut(focus)?.takeUnless { it.folder }?.id
        selected = listOfNotNull(first)
        focus = null
        multiple = true
    }
    fun openFolder(id: String) {
        previewReturn = null
        openGeneration++
        focus = null
        folderBounds = Rect.Zero
        folder = id
    }

    fun hold(id: String, deferShortcut: Boolean = false) {
        presses[id]?.reset()
        if (multiple && item(id)?.folder != true) {
            selected = listOf(id) + (selected - id)
        } else if (shortcut(id) != null) {
            if (multiple) done()
            if (deferShortcut) preDrag = id else focus = id
        }
    }
    fun showHeldShortcut() {
        val id = preDrag ?: return
        preDrag = null
        if (drag == null && resize == null && shortcut(id) != null) focus = id
    }
    fun startDrag(id: String, down: Offset): DeskDrag? {
        val grid = metrics ?: return null
        if (drag != null || resize != null) return null
        val pick = if (multiple) listOf(id) + (selected - id) else listOf(id)
        val items = pick.map { item(it) ?: if (it in ids) DeskItem(it, 0, 0) else return null }
        val rects = items.map {
            val parent = layout.items.firstOrNull { entry -> it.id in entry.members } ?: it
            when {
                parent.id == folder -> childRect(it.id)
                parent.folder && parent != it -> previewRect(it.id, parent, grid)
                else -> null
            } ?: grid.plate(parent)
        }
        // Once a drag wins, the shortcut menu must not pop back up at landing.
        preDrag = null
        focus = null
        return DeskDrag(items, rects, down, folder).also { moving ->
            depth?.takeIf { it.id == id }?.let {
                moving.initialLift = it.lift
                // childRect is already measured inside the focused child
                // transform. Only grid.plate returns an unscaled rectangle.
                if (folder == null) {
                    moving.initialScale = deskFocusScale(items.first(), rects.first().width, it.density, it.lift)
                }
            }
            drag = moving
        }
    }
    fun moveResize(offset: Offset, velocity: Velocity = Velocity.Zero) {
        val session = resize ?: return
        val grid = metrics ?: return
        val raw = offset - session.start
        session.delta = Offset(if (grid.rtl) -raw.x else raw.x, raw.y)
        session.releaseVelocity = deskResizeVelocity(velocity)
    }

    // Only a gesture delivered entirely between display frames has no MOVE sample.
    fun updateResize(offset: Offset, velocity: Velocity = Velocity.Zero) {
        moveResize(offset, velocity)
        val session = resize ?: return
        if (!session.switching) previewResize(session, session.filtered ?: (session.delta - session.origin), velocity)
    }

    fun previewResize(session: DeskResize, delta: Offset, velocity: Velocity = Velocity.Zero) {
        if (resize !== session) return
        val grid = metrics ?: return
        var item = session.anchor
        var motion = delta
        if (session.switching) {
            // C17 changes the decision origin when the filtered finger gets
            // within 40% of a pitch of the new stop. This allows a second turn
            // without bouncing back across the first threshold.
            val current = candidate.items.firstOrNull { it.id == item.id } ?: item
            val point = grid.extent(item) + delta
            val clamped = Offset(point.x.coerceIn(grid.side, grid.w2),
                point.y.coerceIn(grid.side, grid.side + grid.cell.height))
            if ((clamped - grid.extent(current)).getDistance() < .2f * (grid.cell.width + grid.cell.height))
                session.region = current
            item = session.region
            motion = clamped - grid.extent(item)
        }
        // Only the gesture can be constrained by the trailing edge. A menu resize
        // may still request relocation when the existing cell has no room.
        val allowed = grid.allowedResize(item, motion)
        val span = deskResizeSpan(item.w, item.h, allowed, grid.cell, Velocity(
            if (allowed.x == 0f) 0f else velocity.x,
            if (allowed.y == 0f) 0f else velocity.y,
        ))
        if (session.span != span) {
            session.span = span
            preview = if (span.first == session.item.w && span.second == session.item.h) null
                else layout.resize(item.id, span.first, span.second)
        }
    }
    fun finishResize() {
        resize?.released = true
        commit(preview)
        resize = null
        preview = null
    }

    fun updateDrag(d: DeskDrag, now: Long, release: Boolean = false) {
        if (drag !== d || d.destination != null) return
        val grid = metrics ?: return
        val open = activeFolder
        if (open != null) {
            d.dropHint = null
            val spot = d.openSpot
            if (spot != null && !folderBounds.contains(d.pointer)) {
                // Stay on the original target while the panel animates into reach. An
                // actual release outside both regions must be hit-tested on the grid.
                if ((d.pointer - spot).getDistance() <= grid.side * .45f ||
                    !release && now - d.enterTime < 300L) return
            }
            d.openSpot = null
            if (folderBounds.contains(d.pointer)) {
                d.leavingSince = null
                // Cross-folder and mixed selections get one transactional preview.
                // No storage write until release, including a drop on an empty slot.
                if (preview == null || d.placement != null) {
                    val destination = candidate.items.firstOrNull { it.id == open.id } ?: open
                    val external = d.ids.filterNot { it in destination.members }
                    if (external.isNotEmpty()) {
                        preview = candidate.merge(external, open.id, keepFolders = true) ?: return
                    }
                    d.placement = null
                }
                d.hover = null
                val panel = folderGrid?.takeIf { it.folderId == open.id }
                val center = d.center
                if (panel != null && (panel.turning || panel.edgeDirection(center) != 0)) {
                    d.inside = null
                    d.lastSortPoint = null
                    return
                }
                val order = (candidate.items.firstOrNull { it.id == open.id } ?: open).members
                // Use the visual centre and page geometry, including gaps between icons.
                // Until the first layout is available use the nearest measured child.
                val over = panel?.let { order.getOrNull(it.nearestRank(center, order.size)) }
                    ?: order.mapNotNull { id -> childRect(id)?.let { id to (it.center - center).getDistanceSquared() } }
                        .minByOrNull { it.second }?.first
                if (d.lastSortPoint?.let { (it - center).getDistance() > grid.side * .4f } == true) {
                    d.lastSortPoint = null
                }
                if (over != d.inside) {
                    d.inside = over
                    d.sortTime = now
                }
                // Hover waits 200 ms. A deliberate drop inside a visible cell
                // flushes the pending sort even on a fast single move + UP.
                val dropped = release && (panel?.area?.contains(center) ?: (childRect(over.orEmpty())?.contains(center) == true))
                if (over != null && over !in d.moving && (dropped || now - d.sortTime >= 200) && d.lastSortPoint == null) {
                    val block = d.ids.filter { it in order }
                    val others = (order - d.moving).toMutableList()
                    others.addAll(order.indexOf(over).coerceAtMost(others.size), block)
                    d.folderResponses = folderReorderResponses(order, others, panel?.columns ?: 3, d.moving)
                    preview = candidate.sortInFolder(open.id, others)
                    d.lastSortPoint = center
                }
                return
            }
            // OplusFolder.onDragOver gives a finger crossing the edge 200 ms to
            // come back. UP must always resolve against the actual final point.
            if (!release && !folderBounds.isEmpty) {
                val since = d.leavingSince ?: now.also { d.leavingSince = it }
                if (now - since < 200L) {
                    d.inside = null
                    return
                }
            }
            d.leavingSince = null
            // Release logical ownership immediately for the workspace hit test.
            // The drag layer already owns the lifted artwork. Compact the
            // remaining children before the close springs pick their slots.
            exitingFolder = open.withoutDragged(d.moving)
            folder = null
            preview = null
            d.placement = null
            d.inside = null
            d.lastSortPoint = null
            d.hover = null
        }
        val pos = d.center
        val gridOrigin = grid.origin
        // Folder.notifyDrop distinguishes adding a child back from extracting it.
        // Returning to the original plate cancels the workspace reorder.
        val source = item(d.fromFolder)
        if (source != null && source.folder && grid.accepts(source, pos, gridOrigin)) {
            d.reorder.cancel()
            preview = null
            d.placement = null
            d.dropHint = null
            // A closing folder cannot start another acceptance animation.
            // Still honour a quick release on the original plate.
            val closing = exitingFolder?.id == source.id && depth?.folderMotion?.landed == false
            if (closing && !release) {
                d.hover = null
                return
            }
            if (d.hover != source.id) d.enterTime = now
            d.hover = source.id
            if (!release && source.smallFolder && d.head.w == 1 && d.head.h == 1) {
                // FlexibleFolderIcon starts the 800 ms alarm again on each
                // entry. OplusPreviewBackground flashes twice before opening.
                val flash = now - d.enterTime - 800L
                d.sourcePlateAlpha = if (flash in 0L until 600L) {
                    .5f + .5f * kotlin.math.abs(kotlin.math.cos(kotlin.math.PI * (flash % 300L) / 300)).toFloat()
                } else 1f
                if (flash >= 600L) {
                    openFolder(source.id)
                    d.openSpot = d.pointer + grid.plate(source).center - pos
                    d.enterTime = now
                }
            }
            return
        }
        // Hit-test the temporary cell configuration currently on screen. A
        // neighbour already pushed aside must not steal its old cell on UP.
        val target = d.targetAt(grid, candidate, gridOrigin, pos)
        if (d.hover != target?.id) {
            d.hover = target?.id
            d.enterTime = now
        }
        if (target != null) {
            d.dropHint = null
            d.reorder.cancel()
            if (target.folder && target.w == 1 && target.h == 1 && d.head.w == 1 && d.head.h == 1 &&
                now - d.enterTime >= 800) {
                openFolder(target.id)
                d.openSpot = d.pointer + grid.plate(target).center - pos
                d.enterTime = now
            }
            return
        }
        val local = pos - gridOrigin
        val x = (local.x / grid.cell.width - d.head.w * .5f).roundToInt()
        val y = ((local.y - grid.top - grid.side / 2f) / grid.cell.height - (d.head.h - 1) * .5f).roundToInt()
        val column = (if (grid.rtl) grid.columns - x - d.head.w else x).coerceIn(0, grid.columns - d.head.w)
        // Do not settle an icon under the navigation bar. More rows become
        // reachable through intentional edge scrolling, not by dropping twice.
        val last = editRows - d.head.h
        val frame = origin
        val room = frame.y + viewportBottom - gridOrigin.y - grid.top - grid.side
        val visible = if (viewportBottom > 0f) (room / grid.cell.height).toInt() + 1 - d.head.h else last
        val place = column to y.coerceIn(0, visible.coerceIn(0, last))
        if (d.placement != place && !d.reorder.pendingAt(place)) {
            val item = d.head.copy(x = place.first, y = place.second)
            val occupied = candidate.occupiedByDrop(item, d.items, d.moving)
            d.reorder.schedule(place, pos, now, normalIcon = !d.head.folder, occupied = occupied) {
                grid.direction(item, pos, candidate, d.moving, gridOrigin)
            }
        }
        if (d.placement == place) d.reorder.cancel()
        else if (d.reorder.due(pos, now, release)) {
            d.placement = place
            preview = layout.move(d.ids, place.first, place.second, d.reorder.direction, keepFolders = true)
            // Occupancy belongs to this placement. Only visibility follows the pointer and viewport.
            d.placementOutline = preview?.items?.firstOrNull { it.id == d.head.id }?.takeIf(layout::canOutline)
        }
        // The tentative batch arrangement can extend below the viewport.
        // Only outline the head's actual target, never a clamped or pending one.
        val pointer = d.pointer - frame
        val width = root?.size?.width?.toFloat() ?: grid.columns * grid.cell.width
        val top = maxOf(viewportTop, gridOrigin.y - frame.y)
        d.dropHint = if (d.placement == place && y == place.second && x in 0..grid.columns - d.head.w &&
            pointer.y in top..viewportBottom && pointer.x in 0f..width
        ) d.placementOutline else null
    }

    fun finishDrag(d: DeskDrag, accepted: Boolean) {
        if (d !== drag || d.destination != null) return
        if (metrics == null) return cancel()
        val target = d.hover
        val dropped = when {
            !accepted -> null
            target != null && target == d.fromFolder -> {
                val source = item(target) ?: return cancel()
                val external = d.ids.filterNot { it in source.members }
                if (external.isEmpty()) layout else layout.merge(external, target, keepFolders = true)
            }
            target != null -> candidate.merge(d.ids, target, keepFolders = true)
            else -> preview
        }
        val next = dropped?.resolveLastItems()
        d.returning = next == null
        if (d.returning) {
            d.hover = null
            if (d.fromFolder == null && activeFolder != null) exitingFolder = activeFolder
            folder = d.fromFolder
        }
        // UP can resolve a pending alarm in the same frame that commits it.
        // Preserve the source ordering across that snapshot and on rollback.
        d.reorder.finalResponses = if (next == null) deskReorderResponses(candidate, layout, d.moving)
            else deskReorderResponses(layout, next, d.moving)
        commit(next)
        replacing = dropped?.takeIf { it !== next }
        preview = null
        d.dropHint = null
        d.destination = d.ids.indices.map { landingRect(d, it) }
        if (next != null) {
            if (target != null) focus = null
            selected = emptyList()
        }
    }

    // A newly created folder has no measured thumbnails until its first placement.
    // Resolve again as the folder appears or the workspace scale returns to normal.
    fun landingRect(
        d: DeskDrag, index: Int, style: DeskStyle? = null, density: androidx.compose.ui.unit.Density? = null,
    ): Rect {
        // During rollback the old cell may still be several screens above us.
        // The floating icon and scrolling grid must meet at the original spot.
        if (d.returning && d.edgeScrolled) return d.sources[index]
        val grid = metrics ?: return d.sources[index]
        val id = d.ids[index]
        item(id)?.let { return grid.plate(it) }
        val parent = layout.items.firstOrNull { id in it.members } ?: return d.sources[index]
        if (parent.id == folder) {
            if (d.returning) return d.sources[index]
            folderGrid?.takeIf { it.folderId == folder }?.iconBounds(parent.members.indexOf(id))?.let { return it }
            childRect(id)?.takeIf { folderBounds.contains(it.center) }?.let { return it }
            return if (folderBounds.isEmpty) grid.plate(parent) else Rect(folderBounds.center, grid.side / 2f)
        }
        previewRect(id, parent, grid)?.let { return it }
        val plate = grid.plate(parent)
        if (style != null && density != null) {
            return parent.memberBounds(parent.members.indexOf(id), style, density, plate, grid.rtl)
        }
        return Rect(plate.center, grid.side / 8f)
    }
}

private fun Rect.intersectPoint(point: Offset) = Offset(point.x.coerceIn(left, right), point.y.coerceIn(top, bottom))
