package com.mi.oruviax.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

/** Workspace keeps one alarm per drag. Moving inside a cell must not postpone
 * it or change the push direction, even if the pointer crossed the centre. */
internal class DeskReorderAlarm {
    private var pending: Pair<Int, Int>? = null
    private var deadline = 0L
    private var previousTime = -1L
    private var previousPoint = Offset.Zero
    var direction = DeskDirection(1, 0)
        private set
    var finalResponses: Map<String, Float>? = null

    fun cancel() { pending = null }
    fun pendingAt(cell: Pair<Int, Int>) = pending == cell

    fun schedule(cell: Pair<Int, Int>, point: Offset, now: Long, normalIcon: Boolean,
                 occupied: Boolean, direction: () -> DeskDirection) {
        if (pending == cell) return
        pending = cell
        this.direction = direction()
        val delta = point - previousPoint
        val elapsed = now - previousTime
        val speed = maxOf(abs(delta.x), abs(delta.y)) / elapsed.coerceAtLeast(1)
        val delay = when {
            !occupied -> 0L
            normalIcon -> 400L
            previousTime < 0 -> 100L
            elapsed < 50 || speed <= 1f -> 400L
            speed > 2.5f -> 100L
            else -> 400L - ((speed - 1f) * 200f).toLong()
        }
        deadline = now + delay
    }

    fun due(point: Offset, now: Long, release: Boolean): Boolean {
        if (pending == null || (!release && now < deadline)) return false
        pending = null
        previousTime = now
        previousPoint = point
        return true
    }
}

/** ReorderAnimationDelayLogic orders displaced items from the leading edge,
 * changing response once per distinct source row or column in each direction. */
internal fun deskReorderResponses(before: DeskLayout, next: DeskLayout, moving: Set<String>): Map<String, Float> {
    if (before === next) return emptyMap()
    return reorderResponses(before.items, next.items, moving)
}

internal fun folderReorderResponses(
    before: List<String>, next: List<String>, columns: Int, moving: Set<String>,
): Map<String, Float> {
    fun slots(order: List<String>) = order.mapIndexed { i, id -> DeskItem(id, i % columns, i / columns) }
    return reorderResponses(slots(before), slots(next), moving)
}

private fun reorderResponses(
    before: List<DeskItem>, next: List<DeskItem>, moving: Set<String>,
): Map<String, Float> {
    val origins = before.associateBy { it.id }
    val groups = Array(4) { mutableListOf<DeskItem>() }
    for (tile in next) {
        if (tile.id in moving) continue
        val old = origins[tile.id] ?: continue
        when {
            tile.y < old.y -> groups[0] += old
            tile.y > old.y -> groups[1] += old
            tile.x < old.x -> groups[2] += old
            tile.x > old.x -> groups[3] += old
        }
    }
    val responses = mutableMapOf<String, Float>()
    for ((index, group) in groups.withIndex()) {
        fun cell(tile: DeskItem) = if (index < 2) tile.y else tile.x
        val sign = if (index % 2 == 0) 1 else -1
        group.sortBy { cell(it) * sign }
        var last = 0
        var response = .3f
        for (tile in group) {
            if (cell(tile) != last) response += .04f
            responses[tile.id] = response
            last = cell(tile)
        }
    }
    return responses
}

/** Batch release uses the last five pointer-event velocities, not frame
 * positions. Zeroes are excluded independently on each axis. */
internal class DeskMotionSamples {
    private val x = FloatArray(5)
    private val y = FloatArray(5)
    private var index = 0
    private var lastTime = -1L
    private var lastPoint = Offset.Zero
    private var sampled = false

    fun reset() {
        x.fill(0f)
        y.fill(0f)
        index = 0
        lastTime = -1L
        sampled = false
    }

    fun add(point: Offset, now: Long) {
        val dt = now - lastTime
        if (lastTime >= 0 && dt >= 5) {
            val velocity = (point - lastPoint) * (1000f / dt)
            x[index] = velocity.x
            y[index] = velocity.y
            index = (index + 1) % x.size
            sampled = true
        }
        lastTime = now
        lastPoint = point
    }

    private fun mean(axis: FloatArray) = axis.sum() / axis.count { it != 0f }.coerceAtLeast(1)

    fun velocity(fallback: Offset) = if (sampled) Offset(mean(x), mean(y)) else fallback
}
