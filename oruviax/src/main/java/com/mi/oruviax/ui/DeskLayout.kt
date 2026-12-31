package com.mi.oruviax.ui

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sign

@Serializable
internal data class DeskItem(
    val id: String,
    val x: Int,
    val y: Int,
    val w: Int = 1,
    val h: Int = 1,
    val members: List<String> = listOf(id),
    val title: String = "",
    val style: Int = 0,
) {
    // During a drag the last member still belongs to the original folder.
    // A standalone app always has its own ID. No extra field in saved layouts.
    val lastInFolder: Boolean get() = members.size == 1 && members[0] != id
    val folder: Boolean get() = members.size > 1 || lastInFolder

    fun withoutDragged(ids: Set<String>): DeskItem {
        val remaining = members - ids
        return if (remaining.isEmpty() || remaining.size == members.size) this else copy(members = remaining)
    }
}

private const val MaxColumns = 16
private const val MaxRows = 1024
private val readingOrder = compareBy<DeskItem> { it.y }.thenBy { it.x }

private fun DeskItem.overlaps(other: DeskItem) =
    x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h

internal data class DeskDirection(val x: Int, val y: Int) {
    companion object {
        fun from(dx: Float, dy: Float): DeskDirection {
            // CellLayout.computeDirectionVector tests each normalized component against 0.5.
            val quarter = (dx * dx + dy * dy) * .25f
            if (quarter == 0f) return DeskDirection(1, 0)
            return DeskDirection(if (dx * dx > quarter) dx.sign.toInt() else 0,
                if (dy * dy > quarter) dy.sign.toInt() else 0)
        }
    }

    fun attempts(): List<DeskDirection> {
        val opposite = DeskDirection(-x, -y)
        return if (x != 0 && y != 0) listOf(DeskDirection(x, 0), DeskDirection(0, y),
            DeskDirection(-x, 0), DeskDirection(0, -y))
        else listOf(this, opposite, DeskDirection(y, x), DeskDirection(-y, -x))
    }
}

private fun String.folderTitle(): String {
    val name = replace('\n', ' ').replace('\r', ' ').trim()
    return if (name.codePointCount(0, name.length) <= 32) name else name.take(name.offsetByCodePoints(0, 32)).trimEnd()
}

private fun folderId(taken: Set<String>): String {
    var number = 1
    while ("folder:$number" in taken) number++
    return "folder:$number"
}

/** A trial grid lives for one operation. No placement mutates the saved layout. */
private class DeskOccupancy(val columns: Int) {
    private val rows = IntArray(MaxRows)
    private val placed = ArrayList<DeskItem>()
    val footprint: List<DeskItem> get() = placed

    private fun fits(item: DeskItem, x: Int, y: Int): Boolean {
        if (item.w !in 1..2 || item.h !in 1..2 ||
            x !in 0..columns - item.w || y !in 0..MaxRows - item.h) return false
        val mask = ((1 shl item.w) - 1) shl x
        for (row in y until y + item.h) if (rows[row] and mask != 0) return false
        return true
    }

    fun put(item: DeskItem, x: Int = item.x, y: Int = item.y): Boolean {
        if (!fits(item, x, y)) return false
        val mask = ((1 shl item.w) - 1) shl x
        for (row in y until y + item.h) rows[row] = rows[row] or mask
        placed += if (item.x == x && item.y == y) item else item.copy(x = x, y = y)
        return true
    }

    /** Row-major insertion keeps the selection order, including across row breaks. */
    fun insert(item: DeskItem, start: Int = 0): Int? {
        if (start !in 0 until columns * MaxRows) return null
        for (index in start until columns * MaxRows) {
            if (put(item, index % columns, index / columns)) return index + item.w
        }
        return null
    }

    fun relocate(item: DeskItem, vacated: List<DeskItem>): Boolean {
        // A 2×2 moving across four 1×1 icons releases four potential swap cells.
        for (source in vacated) {
            for (dy in 0 until source.h) for (dx in 0 until source.w) {
                if (put(item, source.x + dx, source.y + dy)) return true
            }
        }
        if (item.x !in 0 until columns || item.y !in 0 until MaxRows) return false
        // Search outwards instead of sending a neighbour to the end of the desk.
        for (distance in 1..MaxRows + columns) {
            for (dx in minOf(distance, columns - 1) downTo 0) {
                val dy = distance - dx
                if (put(item, item.x + dx, item.y + dy)) return true
                if (dx > 0 && put(item, item.x - dx, item.y + dy)) return true
                if (dy > 0 && put(item, item.x + dx, item.y - dy)) return true
                if (dy > 0 && dx > 0 && put(item, item.x - dx, item.y - dy)) return true
            }
        }
        return false
    }

    /** Try an intact translation into the nearest free space, using the last
     * reorder direction to break ties. Do not reserve part of a failed move. */
    fun relocateTogether(group: List<DeskItem>, direction: DeskDirection): Boolean {
        if (group.size < 2) return false
        val bottom = placed.maxOfOrNull { it.y + it.h } ?: 0
        val minY = group.minOf { it.y }
        val maxY = group.maxOf { it.y + it.h }
        val minX = group.minOf { it.x }
        val maxX = group.maxOf { it.x + it.w }
        var bestDistance = Int.MAX_VALUE
        var bestAlignment = Int.MIN_VALUE
        var moveX = 0
        var moveY = 0
        for (dy in -minY..minOf(MaxRows - maxY, bottom - minY)) {
            for (dx in -minX..columns - maxX) {
                val distance = dx * dx + dy * dy
                val alignment = dx * direction.x + dy * direction.y
                if (distance > bestDistance || distance == bestDistance && alignment <= bestAlignment) continue
                if (group.any { !fits(it, it.x + dx, it.y + dy) }) continue
                bestDistance = distance
                bestAlignment = alignment
                moveX = dx
                moveY = dy
            }
        }
        if (bestDistance == Int.MAX_VALUE) return false
        for (tile in group) put(tile, tile.x + moveX, tile.y + moveY)
        return true
    }

    fun finish() = DeskLayout(columns, placed.sortedWith(readingOrder))
}

@Serializable
internal data class DeskLayout(val columns: Int, val items: List<DeskItem>) {
    companion object {
        fun initial(columns: Int, ids: List<String>): DeskLayout {
            val width = columns.coerceIn(1, MaxColumns)
            val unique = ids.filter(String::isNotBlank).distinct()
            require(unique.size <= width * MaxRows)
            return DeskLayout(width, unique.mapIndexed { i, id -> DeskItem(id, i % width, i / width) })
        }
    }

    /** Reconcile a saved arrangement with the current catalog, keeping unaffected cells fixed. */
    fun fit(columns: Int, ids: List<String>): DeskLayout {
        val width = columns.coerceIn(1, MaxColumns)
        val grid = DeskOccupancy(width)
        val missing = ids.filter(String::isNotBlank).toMutableSet()
        val taken = missing.toMutableSet()
        val displaced = mutableListOf<DeskItem>()
        for (old in items) {
            val members = old.members.filter(missing::remove)
            if (members.isEmpty()) continue
            val item = when {
                members.size == 1 && old.folder -> DeskItem(members.first(), old.x, old.y)
                else -> {
                    val id = when {
                        members.size == 1 -> members.first()
                        old.id.startsWith("folder:") && old.id !in taken -> old.id
                        else -> folderId(taken)
                    }
                    taken += id
                    old.copy(
                        id = id, members = members, title = if (members.size > 1) old.title.folderTitle() else "",
                        w = old.w.coerceIn(1, minOf(2, width)), h = old.h.coerceIn(1, 2),
                        style = old.style.takeIf { it in 0..2 } ?: 0,
                    )
                }
            }
            if (!grid.put(item)) displaced += item
        }
        for (item in displaced) {
            val x = item.x.coerceIn(0, width - item.w)
            val y = item.y.takeIf { it in 0..MaxRows - item.h } ?: 0
            if (grid.insert(item, y * width + x) == null && grid.insert(item) == null) return initial(width, ids)
        }
        var next = 0
        for (id in missing) next = grid.insert(DeskItem(id, 0, 0), next) ?: return initial(width, ids)
        return grid.finish()
    }

    private data class Selection(val picked: List<DeskItem>, val rest: List<DeskItem>)

    // A folder can move as one tile. Picking its children instead leaves a
    // smaller folder, a single ordinary icon or an empty cell at the source.
    private fun select(ids: List<String>, keepFolders: Boolean): Selection? {
        val selected = ids.toSet()
        if (selected.isEmpty() || selected.size != ids.size) return null
        val picked = mutableMapOf<String, DeskItem>()
        val rest = mutableListOf<DeskItem>()
        for (item in items) {
            if (item.id in selected) {
                if (item.folder && ids.size > 1) return null
                picked[item.id] = item
            } else if (item.folder && item.members.any { it in selected }) {
                val (extracted, remaining) = item.members.partition { it in selected }
                for (id in extracted) picked[id] = DeskItem(id, item.x, item.y)
                if (remaining.isNotEmpty()) {
                    rest += if (remaining.size == 1 && !keepFolders) DeskItem(remaining.first(), item.x, item.y)
                        else item.copy(members = remaining)
                }
            } else {
                rest += item
            }
        }
        return Selection(ids.map { picked[it] ?: return null }, rest)
    }

    fun move(ids: List<String>, x: Int, y: Int, direction: DeskDirection? = null,
        keepFolders: Boolean = false): DeskLayout? {
        if (columns !in 1..MaxColumns || x !in 0 until columns || y !in 0 until MaxRows) return null
        val selection = select(ids, keepFolders) ?: return null
        val head = selection.picked.first()
        return place(selection.picked, selection.rest, x, y, direction ?:
            DeskDirection.from((head.x - x).toFloat(), (head.y - y).toFloat()))
    }

    // C17 CellLayout checks the original occupants, including hidden followers.
    // Only the view being dragged as the head is excluded from this hit test.
    fun canOutline(target: DeskItem) = !target.folder && items.none { it.id != target.id && target.overlaps(it) }

    /** The head can be over an empty slot while a later selection spans an
     * occupied slot, including after wrapping to the next row. */
    fun occupiedByDrop(target: DeskItem, moving: List<DeskItem>, ids: Set<String>): Boolean {
        if (items.any { it.id !in ids && target.overlaps(it) }) return true
        if (moving.size < 2) return false
        val grid = DeskOccupancy(columns)
        if (!grid.put(target)) return true
        var next = target.y * columns + target.x + target.w
        for (i in 1 until moving.size) next = grid.insert(moving[i], next) ?: return true
        return items.any { other -> other.id !in ids && grid.footprint.any(other::overlaps) }
    }

    fun resize(id: String, w: Int, h: Int): DeskLayout? {
        if (columns !in 1..MaxColumns || w !in 1..minOf(2, columns) || h !in 1..2) return null
        val item = items.find { it.id == id } ?: return null
        val dx = if (item.x + w > columns) -1 else (w - item.w).coerceAtLeast(0)
        return place(listOf(item.copy(w = w, h = h)), items - item, item.x, item.y,
            DeskDirection.from(dx.toFloat(), (h - item.h).coerceAtLeast(0).toFloat()))
    }

    // Grow the collision group by one cell at a time. A failed push discards the
    // entire trial, including neighbours picked up along the way.
    private fun push(targets: List<DeskItem>, rest: List<DeskItem>, direction: DeskDirection): DeskLayout? {
        val (dx, dy) = direction
        if (abs(dx) + abs(dy) != 1) return null
        fun blocked(tile: DeskItem) = targets.any(tile::overlaps)
        val pending = rest.toMutableList()
        val cluster = rest.filter(::blocked).toMutableList()
        pending.removeAll(cluster)
        while (cluster.any(::blocked)) {
            val shifted = ArrayList<DeskItem>()
            var index = 0
            while (index < cluster.size) {
                val item = cluster[index++]
                val next = item.copy(x = item.x + dx, y = item.y + dy)
                if (next.x !in 0..columns - next.w || next.y !in 0..MaxRows - next.h) return null
                shifted += next
                val neighbours = pending.iterator()
                while (neighbours.hasNext()) {
                    val neighbour = neighbours.next()
                    if (next.overlaps(neighbour)) {
                        cluster += neighbour
                        neighbours.remove()
                    }
                }
            }
            cluster.clear()
            cluster.addAll(shifted)
        }
        return DeskLayout(columns, (pending + cluster + targets).sortedWith(readingOrder))
    }

    private fun place(
        moving: List<DeskItem>, rest: List<DeskItem>, x: Int, y: Int, direction: DeskDirection,
    ): DeskLayout? {
        val grid = DeskOccupancy(columns)
        val head = moving.first()
        val left = minOf(x, columns - head.w)
        if (!grid.put(head, left, y)) return null
        var next = y * columns + left + head.w
        for (item in moving.drop(1)) next = grid.insert(item, next) ?: return null
        // A batch occupies one rigid footprint. Push the entire collision
        // chain before falling back to relocating a group or individual icons.
        if (rest.any { other -> grid.footprint.any(other::overlaps) }) {
            for (attempt in direction.attempts()) push(grid.footprint, rest, attempt)?.let { return it }
        }

        // Reserve all unrelated cells before solving collisions. Try the
        // vacated footprint first, so an ordinary adjacent drop is a swap.
        val displaced = rest.filterNot { grid.put(it) }.sortedByDescending { it.w * it.h }
        if (grid.relocateTogether(displaced, direction)) return grid.finish()
        for (item in displaced) {
            if (!grid.relocate(item, moving)) return null
        }
        return grid.finish()
    }

    fun merge(ids: List<String>, target: String, keepFolders: Boolean = false): DeskLayout? {
        val destination = items.find { it.id == target } ?: return null
        if (target in ids || ids.any { it in destination.members }) return null
        val (picked, rest) = select(ids, keepFolders) ?: return null
        val members = destination.members + picked.flatMap { it.members }
        val folder = if (destination.folder) destination.copy(members = members) else {
            val taken = items.flatMap { it.members + it.id }.toSet()
            DeskItem(folderId(taken), destination.x, destination.y, destination.w, destination.h, members = members)
        }
        return copy(items = rest.map { if (it.id == target) folder else it })
    }

    // Only the accepted result can be written to disk. Keep each survivor
    // at the logical top-left cell of the folder, even for an expanded plate.
    fun resolveLastItems(): DeskLayout {
        if (items.none { it.lastInFolder }) return this
        return copy(items = items.map {
            if (it.lastInFolder) DeskItem(it.members.single(), it.x, it.y) else it
        })
    }

    fun rename(id: String, title: String) = copy(items = items.map {
        if (it.id == id && it.folder) it.copy(title = title.folderTitle()) else it
    })

    fun style(id: String, style: Int) = copy(items = items.map {
        if (it.id == id && style in 0..2) it.copy(style = style) else it
    })

    fun dissolve(id: String): DeskLayout {
        if (columns !in 1..MaxColumns) return this
        val folder = items.firstOrNull { it.id == id && it.folder } ?: return this
        val grid = DeskOccupancy(columns)
        for (item in items) if (item != folder && !grid.put(item)) return this
        var next = folder.y * columns + folder.x
        for (member in folder.members) {
            val icon = DeskItem(member, 0, 0)
            next = grid.insert(icon, next) ?: grid.insert(icon) ?: return this
        }
        return grid.finish()
    }

    fun sortInFolder(id: String, members: List<String>): DeskLayout {
        val folder = items.find { it.id == id && it.folder } ?: return this
        if (members.size != folder.members.size || members.toSet() != folder.members.toSet()) return this
        return copy(items = items.map { if (it == folder) folder.copy(members = members.toList()) else it })
    }
}
