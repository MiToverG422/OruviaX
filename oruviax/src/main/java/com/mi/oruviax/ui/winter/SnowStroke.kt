package com.mi.oruviax.ui.winter

import kotlin.math.abs

/** Only started on loose snow. Coordinates are dp, timestamps are the touch event's uptime. */
internal class SnowStroke(private val startX: Float, private val downAt: Long) {
    enum class Action { Pending, Roll, Sweep }

    private companion object {
        const val SweepSpeed = 480f // dp/s
        const val SweepTravel = 14f // dp
        const val DecisionMillis = 100L
        const val SmoothingMillis = 14f
    }

    private var lastX = startX
    private var lastAt = downAt
    private var crossedAt = -1L
    private var recent = 0f
    var speed = 0f
        private set
    var action = Action.Pending
        private set
    val started get() = crossedAt >= 0

    fun sample(x: Float, time: Long, pastSlop: Boolean, pressed: Boolean): Action {
        if (action == Action.Roll) return action
        val dt = (time - lastAt).coerceAtLeast(1L)
        val dx = x - lastX
        // Time-weighted velocity recognises an accelerating finger even after
        // a pause. One batched MOVE can contain an entire flick on a busy frame.
        recent = (recent * SmoothingMillis + dx * 1000f) / (SmoothingMillis + dt)
        lastX = x
        lastAt = time
        speed = abs(recent)
        if (action == Action.Sweep || (!started && !pastSlop)) return action

        if (!started) crossedAt = time
        val distance = abs(x - startX)
        val average = distance * 1000f / (time - downAt).coerceAtLeast(1L)
        speed = maxOf(speed, average)
        action = when {
            distance >= SweepTravel && speed >= SweepSpeed -> Action.Sweep
            !pressed || time - crossedAt >= DecisionMillis -> Action.Roll
            else -> Action.Pending
        }
        return action
    }
}
